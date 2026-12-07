package dev.antigravity.fluidengine.account.testing

import dev.antigravity.fluidengine.account.AccountStreams
import dev.antigravity.fluidengine.account.AccountTransport
import dev.antigravity.fluidengine.account.CallResult
import dev.antigravity.fluidengine.account.PampaAccountClient
import dev.antigravity.fluidengine.account.AccountChatCapabilities
import dev.antigravity.fluidengine.account.chat.ChatOptions
import dev.antigravity.fluidengine.account.chat.ChatWire
import dev.antigravity.fluidengine.account.chat.PampaChats
import java.util.Collections
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonObject

/**
 * Ciò che serve al corredo del contratto per far girare uno scenario (M-47, punto 8): una facciata **vera** sopra lo
 * Store che si prova, la scena per provocare i casi, e i controlli che valgono per ogni risposta. Il motore finto la dà
 * con [FakeChatHarness]; il gestore vero (M-20) la darà sopra lo Store di prova, con le capacità che ha già.
 */
interface ChatContractHarness {
  /** La facciata, sopra lo Store che si prova. Ripete subito dopo un esito incerto (le pause sono istantanee). */
  val chats: PampaChats
  val scene: ChatScene
  val clock: FakeChatClock
  /** Le capacità che lo Store sotto prova sa già fare: gli scenari delle altre si saltano (`assume`). */
  val capabilities: Set<String>

  /** Una facciata nuova sopra lo stesso Store: Mail uccisa e ripartita (il permesso si rilegge col saluto). */
  fun restartMail(): PampaChats

  /** Una piccola Mail di prova sopra [facade], col suo disco [disk] (che dura quando Mail riparte). */
  fun mail(facade: PampaChats = chats, disk: ProvaMail.Disk = ProvaMail.Disk()): ProvaMail = ProvaMail(facade, disk) { clock.now }

  /** I difetti di forma visti finora: risposte fuori schema, campi vietati, risposte sopra il tetto. Devono essere zero. */
  fun violations(): List<String>

  /** Una voce con questo `kind` inventato entrerà apposta nella coda: lo schema chiuso la lascia passare. */
  fun expectFutureKind(kind: String)

  /**
   * F8.126 · Il motivo per cui lo Store sotto prova **salta** lo scenario [code] (`B07`, `E04`, …), o `null` se lo fa
   * girare. Serve al gestore vero (M-20), che arriva a passi: ogni scenario saltato ha il suo motivo scritto, e l'elenco
   * si accorcia a ogni passo. Il motore finto non ne salta nessuno.
   */
  fun skip(code: String): String? = null

  /**
   * F8.126b · Il motivo per cui lo Store sotto prova salta l'**esempio** del metodo [method] in `E04` (che prova tutti gli
   * altri), o `null` se lo prova. Così uno scenario non si salta intero per un metodo solo. Il motore finto non ne salta
   * nessuno.
   */
  fun skipExample(method: String): String? = null
}

/**
 * Il corredo sopra il **motore finto**: lo Store finto, un cliente dell'account vero ([PampaAccountClient]) col trasporto
 * che controlla ogni risposta (schema chiuso, campi vietati), e la facciata vera. Gli avvisi del finto vanno al cliente
 * (`onChanged`), come quelli dello Store vero.
 */
class FakeChatHarness(
  override val capabilities: Set<String> = AccountChatCapabilities.ALL.toSet(),
  seed: Long = 47L,
  /** Un trasporto da mettere fra la facciata e il finto (per esempio uno che sbaglia apposta), controllato anche lui. */
  wrap: (AccountTransport) -> AccountTransport = { it },
) : ChatContractHarness {
  val store = FakeChatStore(seed = seed)
  override val scene: ChatScene get() = store
  override val clock: FakeChatClock get() = store.clock
  private val problems = Collections.synchronizedList(ArrayList<String>())
  private val futureKinds = Collections.synchronizedSet(HashSet<String>())
  private val checking = CheckingTransport(wrap(store), problems, futureKinds)

  override var chats: PampaChats = newFacade()
    private set

  private fun newFacade(): PampaChats {
    val client = PampaAccountClient({ store.host }, checking, cache = null, elapsed = { store.clock.now })
    store.onNotice = { what -> runBlocking { client.onChanged(what) } }
    return PampaChats(client, store.streams, ChatOptions(sleep = {}))
  }

  override fun restartMail(): PampaChats = newFacade().also { chats = it }

  override fun violations(): List<String> = synchronized(problems) { problems.toList() } + store.violations

  override fun expectFutureKind(kind: String) {
    futureKinds += kind
  }
}

/**
 * Un trasporto che passa le chiamate allo Store e **controlla ogni risposta** dei metodi `chat.*`: lo schema chiuso del
 * metodo e la prova dei campi vietati. Lo stesso controllo, sopra il gestore vero, è la prova F7.C di § 1.6.
 */
class CheckingTransport(
  private val inner: AccountTransport,
  private val problems: MutableList<String>,
  private val futureKinds: Set<String> = emptySet(),
) : AccountTransport {
  override fun call(authority: String, method: String, request: JsonObject): CallResult {
    val r = inner.call(authority, method, request)
    if (r is CallResult.Ok && (method in ChatWire.METHODS || method == ChatWire.WIPE_DONE)) {
      problems += ChatSchemas.checkReply(method, r.json, futureKinds).map { "schema: $it" }
      problems += ChatForbidden.scan(r.json, method).map { "vietato: $it" }
    }
    return r
  }
}

/** Una porta dei flussi qualunque, per chi costruisce una facciata a mano nelle prove. */
fun AccountStreams.Companion.none(): AccountStreams = object : AccountStreams {
  override fun openWrite(uri: String) = throw java.io.IOException("nessuna porta dei flussi")
  override fun openRead(uri: String) = throw java.io.IOException("nessuna porta dei flussi")
}
