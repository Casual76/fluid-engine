package dev.antigravity.fluidengine.diagnostics

import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

// F8.24 · Il registro circolare (`segnala-problema`): gli ultimi eventi dell'app, in memoria e mai sul disco, che una
// segnalazione allega solo se l'utente lo lascia, dopo averli visti. I dati personali si tolgono **prima di uscire**
// ([FluidPrivacyScrubber]), e la regola per chi scrive è semplice: si scrive cosa è successo, non i dati («sincronizzate
// 3 note», non il titolo delle note). I rapporti automatici della diagnostica non lo portano mai.

/** Quanto è grave un evento del registro. */
enum class FluidLogLevel(val mark: Char) {
  Info('I'),
  Warning('W'),
  Error('E'),
}

/** Un evento del registro: l'ora, il livello, il nome del pezzo dell'app ([tag]) e la frase. */
class FluidLogEvent(val timeMillis: Long, val level: FluidLogLevel, val tag: String, val message: String)

/**
 * Il registro circolare dell'app: gli ultimi [Capacity] eventi in memoria. Si scrive da qualunque filo, costa una riga
 * in un array (nessun disco, nessuna rete), e si legge solo per una segnalazione.
 *
 * ```kotlin
 * FluidLog.event("sync", "Sincronizzate 3 note")
 * FluidLog.warn("rete", "Timeout dopo 15 s")
 * ```
 */
object FluidLog {
  /** Quanti eventi si tengono (a occhio, 26/11/2026: qualche minuto di uso normale). */
  const val Capacity: Int = 200

  /** La lunghezza massima di una frase: il resto si taglia. */
  const val MaxMessageLength: Int = 300

  private val lock = Any()
  private val events = arrayOfNulls<FluidLogEvent>(Capacity)
  private var next = 0
  private var size = 0

  @Volatile
  internal var clock: () -> Long = System::currentTimeMillis

  /** Un evento normale. */
  fun event(tag: String, message: String) = add(FluidLogLevel.Info, tag, message)

  /** Qualcosa che non va, ma l'app continua. */
  fun warn(tag: String, message: String) = add(FluidLogLevel.Warning, tag, message)

  /** Un errore. Solo la frase: mai il messaggio di un'eccezione, che può contenere i dati. */
  fun error(tag: String, message: String) = add(FluidLogLevel.Error, tag, message)

  /** Aggiunge un evento di livello [level]. */
  fun add(level: FluidLogLevel, tag: String, message: String) {
    val event = FluidLogEvent(clock(), level, tag.take(32), message.take(MaxMessageLength))
    synchronized(lock) {
      events[next] = event
      next = (next + 1) % Capacity
      if (size < Capacity) size++
    }
  }

  /** Gli eventi, dal più vecchio, **così come sono stati scritti**: solo per l'app, mai per uscire dal telefono. */
  fun snapshot(): List<FluidLogEvent> = synchronized(lock) {
    List(size) { i -> events[(next - size + i + Capacity) % Capacity]!! }
  }

  /**
   * Le ultime [limit] righe pronte per uscire: l'ora, il livello, il pezzo e la frase **coi dati personali tolti**
   * ([FluidPrivacyScrubber.scrub]). È quello che una segnalazione mostra e allega.
   */
  fun export(limit: Int = Capacity, zone: ZoneId = ZoneId.systemDefault()): List<String> {
    val formatter = DateTimeFormatter.ofPattern("HH:mm:ss").withZone(zone)
    return snapshot().takeLast(limit.coerceAtLeast(0)).map { e ->
      "${formatter.format(Instant.ofEpochMilli(e.timeMillis))} ${e.level.mark} ${FluidPrivacyScrubber.scrub(e.tag)}: ${FluidPrivacyScrubber.scrub(e.message)}"
    }
  }

  /** Svuota il registro. */
  fun clear() {
    synchronized(lock) {
      events.fill(null)
      next = 0
      size = 0
    }
  }
}
