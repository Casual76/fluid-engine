package dev.antigravity.fluidengine.ai.live.testing

import dev.antigravity.fluidengine.ai.live.LiveHandshakeException
import dev.antigravity.fluidengine.ai.live.LiveSocket
import dev.antigravity.fluidengine.ai.live.LiveTransport
import java.io.IOException
import java.util.Collections
import kotlinx.coroutines.channels.Channel
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject

/**
 * P-65a · **Un WebSocket finto**, coi due capi: la sessione usa [receive]/[send]/[close] come un canale vero; la prova fa il
 * servizio con [serverSend], [serverReceive] e [serverClose]. Niente rete, niente risposte vere: i messaggi del servizio si
 * costruiscono con [GeminiLiveMessages], sullo schema della documentazione.
 */
class FakeLiveSocket : LiveSocket {
  private val toClient = Channel<String>(Channel.UNLIMITED)
  private val toServer = Channel<String>(Channel.UNLIMITED)

  /** Tutto quello che la sessione ha mandato, in ordine. */
  val sent: MutableList<String> = Collections.synchronizedList(mutableListOf())

  /** Vero se l'ha chiuso la sessione (non il servizio). */
  @Volatile var closedByClient: Boolean = false
    private set

  @Volatile override var closeCode: Int? = null
    private set

  @Volatile override var closeReason: String? = null
    private set

  override suspend fun receive(): String? = toClient.receiveCatching().getOrNull()

  override suspend fun send(text: String) {
    if (closeCode != null) throw IOException("canale chiuso")
    sent += text
    toServer.trySend(text)
  }

  override fun close(code: Int, reason: String) {
    if (closeCode != null) return
    closedByClient = true
    closeCode = code
    closeReason = reason
    toClient.close()
    toServer.close()
  }

  /** Il servizio manda un messaggio (un JSON costruito con [GeminiLiveMessages]). */
  fun serverSend(message: String) {
    toClient.trySend(message)
  }

  /** Il prossimo messaggio della sessione, o null se il canale e' chiuso. */
  suspend fun serverReceive(): String? = toServer.receiveCatching().getOrNull()

  /** Il prossimo messaggio della sessione, gia' letto come JSON. */
  suspend fun serverReceiveJson(): JsonObject? = serverReceive()?.let { Json.parseToJsonElement(it) as JsonObject }

  /** Il servizio chiude col codice (1006 = la rete caduta, senza frame di chiusura). I messaggi gia' mandati arrivano prima. */
  fun serverClose(code: Int, reason: String = "") {
    if (closeCode != null) return
    closeCode = code
    closeReason = reason
    toClient.close()
    toServer.close()
  }

  /** La rete che cade. */
  fun drop() = serverClose(1006, "rete")

  override fun toString(): String = "FakeLiveSocket(closeCode=$closeCode)"
}

/** Un'apertura del canale: l'indirizzo e le intestazioni che la sessione ha usato, e il canale. */
class FakeLiveConnection(val url: String, val headers: Map<String, String>, val socket: FakeLiveSocket) {
  override fun toString(): String = "FakeLiveConnection(${headers.keys})"
}

/**
 * P-65a · **Il trasporto finto.** Ogni [connect] crea un [FakeLiveSocket] e lo mette in [connections] e in [next]. [refuse]
 * fa rispondere all'apertura con un codice HTTP; [failNext] la fa cadere per la rete.
 */
class FakeLiveTransport : LiveTransport {
  val connections: MutableList<FakeLiveConnection> = Collections.synchronizedList(mutableListOf())
  private val arrivals = Channel<FakeLiveConnection>(Channel.UNLIMITED)

  /** Se torna un codice HTTP, l'apertura si rifiuta con quello ([LiveHandshakeException]). */
  @Volatile var refuse: ((url: String, headers: Map<String, String>) -> Int?)? = null

  /** Le prossime [n] aperture cadono per la rete (`IOException`). */
  @Volatile var failNext: Int = 0

  /** Chiamato a ogni apertura riuscita, prima di restituire il canale: il servizio scritto con [liveScript] si aggancia qui. */
  @Volatile var onConnect: ((FakeLiveConnection) -> Unit)? = null

  override suspend fun connect(url: String, headers: Map<String, String>): LiveSocket {
    if (failNext > 0) {
      failNext--
      throw IOException("rete finta assente")
    }
    refuse?.invoke(url, headers)?.let { throw LiveHandshakeException(it, "") }
    val connection = FakeLiveConnection(url, headers, FakeLiveSocket())
    connections += connection
    arrivals.trySend(connection)
    onConnect?.invoke(connection)
    return connection.socket
  }

  /** La prossima apertura, quando arriva. */
  suspend fun next(): FakeLiveConnection = arrivals.receive()

  override fun toString(): String = "FakeLiveTransport(${connections.size} aperture)"
}
