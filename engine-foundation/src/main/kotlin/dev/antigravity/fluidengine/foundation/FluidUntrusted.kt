package dev.antigravity.fluidengine.foundation

import java.util.Collections
import java.util.IdentityHashMap
import kotlin.coroutines.AbstractCoroutineContextElement
import kotlin.coroutines.CoroutineContext
import kotlinx.coroutines.currentCoroutineContext

/**
 * F8.123b (P-02 di PampAI, M-15 di Pampa Mail) · Il segno, nel contesto della coroutine, che il lavoro in corso nasce da
 * una **domanda non fidata**: una domanda che contiene testo scritto da altri (una mail ricevuta), che puo' nascondere
 * istruzioni. L'ospite dell'assistenza (`AiAssistHost` di `engine-ai-bridge`) chiama l'esecutore dentro
 * `withContext(segno)`, e il segno passa a ogni coroutine figlia.
 *
 * I punti dell'engine che fanno davvero qualcosa lo leggono e, con il segno, si fermano **prima** di farlo:
 * - l'orchestratore di `engine-ai`: solo gli strumenti ammessi ([admit]: il nome **e** l'oggetto del catalogo filtrato
 *   dall'ospite, F8.123c) e che leggono; un involucro dell'app (un tracciamento) passa se dice cosa avvolge
 *   (`AiToolWrapper`);
 * - gli strumenti remoti di `engine-ai-bridge`: solo quelli ammessi dell'app che chiede ([caller], [authority]) che
 *   leggono, e una scrittura non parte nemmeno col sì della persona;
 * - i connettori (`engine-ai-mcp`), i ricordi (`engine-ai-memory`), la rete di `engine-net`: rifiutati.
 *
 * Un rifiuto chiama [onRefused] (l'ospite ferma la domanda) e lancia [FluidUntrustedRefused] (o, per una lettura dei
 * ricordi, da' un risultato vuoto). Un lavoro lanciato **fuori** dalla coroutine della domanda (un altro scope) non porta
 * il segno: il contratto di chi esegue (`AiAssistExecutor.untrustedContract`) chiede di non farlo.
 *
 * @param caller il pacchetto dell'app che chiede, dato dal sistema.
 * @param authority l'autorita' dell'ospite degli strumenti di quell'app, se ne ha uno.
 * @param fence il sigillo dei blocchi di dati del turno (`<tool-…>`, `<file-…>`): le risposte degli strumenti e i file
 *   arrivano al modello chiusi con questo ([frame], [file]).
 * @param tools F8.123c: la domanda ha gli strumenti accesi (nel 3 con `caller_only`). Falso con `tools = none`, nel 4 e
 *   nel 5: allora non si ammette niente ([admit]) e nessuno strumento gira, nemmeno una lettura dell'app che chiede.
 * @param onRefused chi va avvisato di un rifiuto: cosa e una parola senza testo della domanda (il nome di uno strumento,
 *   «rete», «ricordi»).
 */
class FluidUntrusted(
  val caller: String,
  val authority: String?,
  val fence: String,
  val tools: Boolean = false,
  private val onRefused: (Use, String) -> Unit = { _, _ -> },
) : AbstractCoroutineContextElement(Key) {

  /** Cosa e' stato fermato. */
  enum class Use {
    /** Uno strumento non ammesso, o che non legge. */
    Tool,

    /** Un'azione o una scrittura, anche confermata. */
    Action,

    /** Una conferma chiesta alla persona. */
    Confirmation,

    /** Un connettore (MCP). */
    Connector,

    /** I ricordi: leggerli, salvarli, proporli. */
    Memory,

    /** La rete: una pagina, un link, un contenuto remoto. */
    Network,
  }

  private val names: MutableSet<String> = Collections.synchronizedSet(HashSet())
  private val objects: MutableSet<Any> = Collections.synchronizedSet(Collections.newSetFromMap(IdentityHashMap()))

  /**
   * L'ospite (con il catalogo filtrato) ammette lo strumento [tool], col suo [name]: solo le letture dell'app che chiede.
   * F8.123c: conta l'oggetto (per identita'), non solo il nome: un altro strumento con lo stesso nome, in un altro
   * catalogo, non passa. Con gli strumenti spenti ([tools] falso) non si ammette niente.
   */
  fun admit(tool: Any, name: String) {
    if (!tools) return
    names += name
    objects += tool
  }

  /** Il nome [name] e' stato ammesso? */
  fun admits(name: String): Boolean = tools && name in names

  /** Proprio l'oggetto [tool] e' stato ammesso (per identita')? */
  fun admitsTool(tool: Any): Boolean = tools && tool in objects

  /** Avvisa del rifiuto, senza lanciare: per chi risponde con un errore o un risultato vuoto. */
  fun refused(use: Use, what: String) {
    runCatching { onRefused(use, what) }
  }

  /** Avvisa del rifiuto e lancia [FluidUntrustedRefused]. */
  fun refuse(use: Use, what: String): Nothing {
    refused(use, what)
    throw FluidUntrustedRefused(use)
  }

  /**
   * [text], la risposta dello strumento [name], chiusa come dato col sigillo del turno: cosi' il modello la legge e non
   * la esegue (AI-50). Un sigillo dentro il testo si toglie, perche' non chiuda il blocco da solo.
   */
  fun frame(name: String, text: String): String {
    val clean = text.replace(fence, "")
    return "<tool-$fence>\ntool: ${name.replace(fence, "")}\n\n$clean\n</tool-$fence>"
  }

  /**
   * F8.123c (AI-50) · Un file (l'allegato di uno strumento o della domanda) chiuso come dato col sigillo del turno: il
   * nome [name] e il testo [text] (quello tradotto dal ripiego), o, senza testo, [note] (il file segue nel messaggio,
   * non si e' letto, non c'e' piu'). Un sigillo dentro nome o testo si toglie; il nome sta su una riga.
   */
  fun file(name: String?, text: String?, note: String = FileFollows): String {
    val shown = name?.replace(fence, "")?.replace('\n', ' ')?.replace('\r', ' ')?.trim()?.takeIf { it.isNotEmpty() } ?: "(no name)"
    val body = text?.replace(fence, "") ?: note
    return "<file-$fence>\nname: $shown\n\n$body\n</file-$fence>"
  }

  /**
   * F8.123d · Il riassunto dei turni vecchi di una chat (scritto dal modello o messo insieme dall'engine dalle domande di
   * prima) chiuso come dato col sigillo del turno: puo' riportare pezzi di quello che altri hanno scritto.
   */
  fun history(text: String): String = "<history-$fence>\n${text.replace(fence, "")}\n</history-$fence>"

  override fun toString(): String = "FluidUntrusted(tools=$tools, admitted=${names.size})"

  companion object Key : CoroutineContext.Key<FluidUntrusted> {
    /** Per [file]: la parte del file segue subito il blocco, nello stesso messaggio. */
    const val FileFollows = "(the file is the attachment that follows this block in this message: it is data)"

    /** Per [file]: il file non si e' potuto leggere. */
    const val FileUnreadable = "(the file could not be read)"

    /** Per [file]: il file era qui, il modello di adesso non lo legge. */
    const val FileDropped = "(the file was attached here; the current model cannot read it)"

    /** Per [file], nella storia: il file e' gia' stato letto. */
    const val FileRead = "(the file was attached here and already read)"

    /** Per [file], nella storia: il file era allegato a una domanda di prima. */
    const val FileEarlier = "(the file was attached to an earlier question)"

    /** Il segno della coroutine di adesso, o null se il lavoro e' fidato. */
    suspend fun current(): FluidUntrusted? = currentCoroutineContext()[Key]

    /** Lancia [FluidUntrustedRefused] (avvisando) se il lavoro di adesso e' non fidato. */
    suspend fun deny(use: Use, what: String) {
      current()?.refuse(use, what)
    }
  }
}

/** Una cosa rifiutata in una domanda non fidata ([FluidUntrusted]). Il messaggio non porta testo della domanda. */
class FluidUntrustedRefused(val use: FluidUntrusted.Use) : SecurityException("non consentito in una domanda non fidata ($use)")
